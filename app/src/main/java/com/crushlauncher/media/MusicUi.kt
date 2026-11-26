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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import androidx.compose.ui.graphics.nativeCanvas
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
fun MusicBackdrop(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val enabled by remember { Prefs(context).string("music.tintBackdrop", "true") }.collectAsState("true")
    if (enabled != "true") return
    MusicActive() // keeps the source polling so the glow can appear; audio levels are only tapped once it is visible
    val ready by Music.ready.collectAsState()
    val playing = Music.nowPlaying.collectAsState().value?.isPlaying == true
    val fade by animateFloatAsState(if (playing && ready) 1f else 0f, startFade(1500), label = "backdrop")
    if (fade <= 0.01f) return // nothing composed below: no clock, no audio levels, no drawing
    val colors by Music.palette.collectAsState()
    val time = rememberClock(playing)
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
    Canvas(modifier.fillMaxSize()) { band.draw(this, levels(), time.value, fade, c0.value, c1.value, c2.value) }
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

/** Settings' "Glow sensitivity" (stored value) to the gain on the raw sound levels. */
internal val GLOW_SENSITIVITY = listOf("Low" to "low", "Normal" to "normal", "High" to "high", "Max" to "max")
/**
 * A band's level against its own recent peak (the peak falls back over a few seconds), so the quiet highs move as much as the
 * bass. [peak] is updated in place at [i]; below [floor] the level stays small, so silence stays still.
 */
internal fun bandNorm(v: Float, peak: FloatArray, i: Int, dt: Float, floor: Float = 0.06f): Float {
    peak[i] = max(v, peak[i] * exp(-dt.coerceIn(0f, 0.1f) / 3f))
    return (v / max(peak[i], floor)).coerceIn(0f, 1f)
}

internal fun glowGain(pref: String?) = when (pref) { "low" -> 0.9f; "high" -> 2.1f; "max" -> 3f; else -> 1.5f }

/** Crest height as a share of the screen height: at most [WAVE_MAX] (full loudness, layer 0, shape 1), low when quiet. */
internal fun waveCrest(level: Float, layer: Int, shape: Float) =
    (0.03f + (WAVE_MAX - 0.03f) * level.coerceIn(0f, 1f)) * (1f - 0.18f * layer) * shape.coerceIn(0f, 1f)

// Bass punches hardest; the mids (where the voice sits) pulse softer and longer, so they follow syllables; the treble edges barely flick.
private val HIT_DECAY = floatArrayOf(0.18f, 0.22f, 0.24f, 0.28f)
private val HIT_SCALE = floatArrayOf(1f, 0.75f, 0.6f, 0.3f)

/** How hard a band hit is: its level's jump above its recent average, scaled to 0..1 (0 when it isn't rising). */
internal fun bandHit(level: Float, avg: Float): Float = ((level - avg * 1.1f) * 2.5f).coerceIn(0f, 1f)

/** Linear up to 0.75, then eases into 1 without ever reaching a hard edge (no flat clipped plateau). */
internal fun softKnee(x: Float): Float = if (x <= 0.75f) max(0f, x) else 0.75f + 0.25f * (1f - exp(-(x - 0.75f) / 0.25f))

/** One control point's level: jumps up fast, falls back over [release] seconds (shorter for the busy highs). */
internal fun attackRelease(prev: Float, target: Float, dt: Float, release: Float = 0.45f, attack: Float = 0.035f): Float {
    val tau = if (target > prev) attack else release
    return prev + (target - prev) * (1f - exp(-dt.coerceIn(0f, 0.1f) / tau))
}

/**
 * The bottom glow: three overlapping liquid waves hugging the bottom edge, like a voice assistant listening. Each layer is a
 * triangle mesh with a colour per vertex (palette colours drifting along the width) that fades to nothing at its own crest,
 * so there is no hard edge anywhere. The centre follows bass, the left lower mids and the right upper mids (smooth weights
 * along x); highs add a quick shimmer to the brightness. All arrays and the paint are reused: a frame allocates nothing.
 */
private class WaveBand {
    // Per column weights of the four bands: bass in the centre, low mids, high mids and treble further out to both sides.
    private val wb = FloatArray(COLS); private val wlm = FloatArray(COLS); private val whm = FloatArray(COLS); private val wt = FloatArray(COLS)
    private val own = FloatArray(COLS) // each control point's own attack/release level
    private val rel = FloatArray(COLS) // its release time: slow in the bass centre, quick at the high edges
    private val peaks = FloatArray(4)
    private var env = 0f // eases in when sound starts (the per-band peaks would otherwise jump straight to full), out when it stops
    private var last = -1f
    var gain = 1.5f
    // Quick hits per band (bass, low mids, high mids, treble): a jump above the band's own recent average punches its region up.
    private val bandAvg = FloatArray(4)
    private val kicks = FloatArray(4)
    private val hits = FloatArray(COLS)
    private val verts = FloatArray(COLS * 3 * 2)
    private val cols = IntArray(COLS * 3)
    private val idx = ShortArray((COLS - 1) * 12)
    // Screen blend (1-(1-a)(1-b)): never darkens, so over the wallpaper and the dark page alike it reads as light passing across, not paint.
    private val paint = android.graphics.Paint().apply { isDither = true; xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN) }

    init {
        fun g(d: Float, c: Float, s: Float) = exp(-((d - c) / s) * ((d - c) / s))
        for (k in 0 until COLS) {
            val d = abs(k / (COLS - 1f) - 0.5f) * 2f // 0 centre, 1 edge
            val a = g(d, 0f, 0.26f); val b = g(d, 0.4f, 0.24f); val c = g(d, 0.7f, 0.22f); val e = g(d, 1f, 0.13f) // mids (the voice) get the width, treble a thin edge
            val s = a + b + c + e
            wb[k] = a / s; wlm[k] = b / s; whm[k] = c / s; wt[k] = e / s
            rel[k] = 0.45f - 0.12f * d * d // the edges fall back a little quicker than the centre, never jittery
        }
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
        val dt = if (last < 0f) 1f else t - last
        last = t
        // Each band against its own recent peak, so the edges (highs) are as lively as the centre (bass).
        val nb = bandNorm(l.bass, peaks, 0, dt); val nl = bandNorm(l.lowMid, peaks, 1, dt)
        // Treble against a higher floor: faint hiss and cymbal wash must not read as full level at the edges.
        val nh = bandNorm(l.highMid, peaks, 2, dt); val nt = bandNorm(l.treble, peaks, 3, dt, floor = 0.15f) * 0.7f
        val sounding = l.bass + l.lowMid + l.highMid + l.treble > 0.002f
        env = if (sounding) min(1f, env + dt.coerceIn(0f, 0.1f) * 1000f / RAMP_MS) else max(0f, env - dt.coerceIn(0f, 0.1f) / 0.8f)
        val ease = env * env * (3f - 2f * env)
        for (k in 0 until COLS) { // raw levels, so the attack is quick; the release is slow in the centre, quick at the edges
            // The capture is mono: the two sides get their own flutter so they never move as a mirror image.
            val side = if (k < COLS / 2) 0f else 1.7f
            val flutter = 1f + 0.08f * wt[k] * sin(t * 4.1f + k * 0.9f + side) + 0.06f * whm[k] * sin(t * 2.7f + k * 0.5f + side)
            val target = (wb[k] * nb + wlm[k] * nl + whm[k] * nh + wt[k] * nt) * flutter * 0.85f
            own[k] = attackRelease(own[k], (target * gain * ease).coerceIn(0f, 1f), dt, rel[k])
        }
        // A hit in any band jumps at once and is gone in ~0.1-0.18 s (highs quicker), so each region pulses on its own beats.
        val d = dt.coerceIn(0f, 0.1f)
        for (b in 0 until 4) {
            val n = when (b) { 0 -> nb; 1 -> nl; 2 -> nh; else -> nt }
            bandAvg[b] += (n - bandAvg[b]) * (1f - exp(-d / 0.35f))
            kicks[b] = max(kicks[b] * exp(-d / HIT_DECAY[b]), bandHit(n, bandAvg[b]) * HIT_SCALE[b] * gain * ease)
        }
        for (k in 0 until COLS) hits[k] = wb[k] * kicks[0] + wlm[k] * kicks[1] + whm[k] * kicks[2] + wt[k] * kicks[3]
        for (j in 0 until LAYERS) {
            for (k in 0 until COLS) {
                val u = k / (COLS - 1f)
                // A slow wave runs along the width, so the shape moves even when the level holds.
                val run = 0.32f * sin(twoPi * 1.6f * u - t * (1.3f + 0.35f * j) + j * 2.1f)
                // The steady level leaves headroom (x0.7) for the hits; a soft knee rounds the top off instead of a flat clipped plateau.
                val lvl = softKnee(own[k] * (1f + run) * 0.7f + hits[k] * 0.55f)
                // Long wavelengths, each layer drifting sideways at its own speed and direction.
                val shape = 0.66f + 0.22f * sin(twoPi * 1.1f * u + t * (0.55f + 0.15f * j) * (if (j == 1) -1f else 1f) + j * 2.1f) +
                    0.12f * sin(twoPi * 2.3f * u - t * (0.45f + 0.1f * j) + j * 1.3f)
                // In silence it settles to a low, faint rest instead of drifting at full presence.
                val crest = h * waveCrest(lvl, j, shape) * (0.4f + 0.6f * ease)
                val shimmer = 1f + 0.25f * l.treble * (0.5f + 0.5f * sin(t * 3.1f + u * 9f + j * 1.7f))
                val a = (fade * (0.048f + 0.078f * lvl) * (1f - 0.2f * j) * shimmer * (0.3f + 0.7f * ease)).coerceIn(0f, 1f)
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

/** A deep wash of the cover's dominant colour over the whole of Home's background: fades in with playback, holds while paused, fades out when stopped. */
@Composable
fun MusicWash() {
    val context = LocalContext.current
    val enabled by remember { Prefs(context).string("music.tintBackdrop", "true") }.collectAsState("true")
    if (enabled != "true") return
    MusicActive()
    val on = Music.ready.collectAsState().value && Music.nowPlaying.collectAsState().value != null
    val fade = animateFloatAsState(if (on) 1f else 0f, startFade(1500), label = "wash")
    val first = Music.palette.collectAsState().value.firstOrNull() ?: Color.Transparent
    val c = rememberSnapFirstColor(lerp(first, Color.Black, 0.2f), startFade(1500), lerp(Color.Transparent, Color.Black, 0.2f))
    Spacer(Modifier.fillMaxSize().drawBehind { val f = fade.value; if (f > 0.001f) drawRect(c.value, alpha = 0.10f * f) })
}
